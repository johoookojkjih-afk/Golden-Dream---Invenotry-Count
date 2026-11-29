package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.InventoryItem
import com.example.data.model.MessageTagPriority
import com.example.data.model.TaggedItemRef
import com.example.data.model.TeamMessage
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.tabularMono
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun TeamChatScreen(
    uiState: UiState<TeamChatUiModel>,
    isMutating: Boolean,
    onSendMessage: (
        text: String,
        tag: MessageTagPriority,
        taggedItems: List<InventoryItem>,
        onComplete: () -> Unit,
    ) -> Unit,
    onDeleteMessage: (
        message: TeamMessage,
        onComplete: () -> Unit,
    ) -> Unit = { _, done -> done() },
    onTaggedItemClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val timeFormatter = remember { SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()) }
    val haptics = LocalHapticFeedback.current
    var draftText by remember { mutableStateOf("") }
    var selectedPriority by remember { mutableStateOf(MessageTagPriority.NOTE) }
    val selectedTaggedItems = remember { mutableStateListOf<InventoryItem>() }
    var showTagPicker by remember { mutableStateOf(false) }
    var deletingMessage by remember { mutableStateOf<TeamMessage?>(null) }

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
                val model = uiState.data
                val listState = rememberLazyListState()
                val scope = rememberCoroutineScope()
                val showJumpToLatest by remember {
                    derivedStateOf { listState.canScrollForward }
                }

                LaunchedEffect(model.messages.size) {
                    if (model.messages.isNotEmpty()) {
                        listState.animateScrollToItem(model.messages.size - 1)
                    }
                }

                val activeMentionQuery = remember(draftText) { extractActiveMentionQuery(draftText) }
                var mentionSuggestions by remember { mutableStateOf<List<InventoryItem>>(emptyList()) }
                LaunchedEffect(activeMentionQuery, model.items) {
                    if (activeMentionQuery == null) {
                        mentionSuggestions = emptyList()
                    } else {
                        if (activeMentionQuery.isNotEmpty()) {
                            delay(120L)
                        }
                        mentionSuggestions = withContext(Dispatchers.Default) {
                            val q = activeMentionQuery.lowercase()
                            model.items.filter { item ->
                                q.isEmpty() ||
                                    item.sku.lowercase().contains(q) ||
                                    item.name.lowercase().contains(q)
                            }.take(8)
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .widthIn(max = 880.dp)
                        .fillMaxSize()
                        .imePadding(),
                ) {
                    // Header info strip
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Forum,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column {
                                    Text(
                                        text = "TEAM CHAT & SKU TAGGING",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "Type @SKU to quick-tag or tap Tag Item · Tap any SKU chip to inspect",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = "${model.messages.size}",
                                    style = MaterialTheme.typography.labelMedium.tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }

                    // Messages feed
                    if (model.messages.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ErpEmptyState(
                                    icon = Icons.Rounded.Forum,
                                    title = "Coordinate physical counts in real time",
                                    subtitle = "Tag specific SKUs with shortage alerts, expiry warnings, or recount notes so teammates can tap straight into the item.",
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    AssistChip(
                                        onClick = {
                                            selectedPriority = MessageTagPriority.SHORTAGE_ALERT
                                            draftText = "Shortage check needed on @"
                                        },
                                        label = { Text("Shortage check") },
                                    )
                                    AssistChip(
                                        onClick = {
                                            selectedPriority = MessageTagPriority.EXPIRY_WARNING
                                            draftText = "Near-expiry batch found for @"
                                        },
                                        label = { Text("Expiry alert") },
                                    )
                                    AssistChip(
                                        onClick = {
                                            selectedPriority = MessageTagPriority.URGENT
                                            draftText = "Recount requested in depot for @"
                                        },
                                        label = { Text("Recount request") },
                                    )
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("team_chat_message_list"),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(
                                    items = model.messages,
                                    key = { it.id },
                                    contentType = { "chat_message" },
                                ) { msg ->
                                    val isMine = msg.senderUid == model.currentUserId
                                    val tsText = msg.createdAt?.toDate()?.let { timeFormatter.format(it) } ?: "Syncing…"
                                    TeamMessageBubble(
                                        message = msg,
                                        isMine = isMine,
                                        timestampText = tsText,
                                        onTaggedItemClick = onTaggedItemClick,
                                        onRequestDelete = if (isMine) {
                                            { deletingMessage = msg }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                            if (showJumpToLatest && model.messages.isNotEmpty()) {
                                Surface(
                                    onClick = {
                                        scope.launch {
                                            listState.animateScrollToItem(model.messages.size - 1)
                                        }
                                    },
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(999.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 12.dp, bottom = 8.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowDownward,
                                            contentDescription = "Jump to latest message",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Text(
                                            text = "Latest",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Live @mention autocomplete bar above composer
                    if (mentionSuggestions.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                                .testTag("chat_mention_suggestions"),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AlternateEmail,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = "Tap an SKU to tag (${mentionSuggestions.size})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    mentionSuggestions.forEach { item ->
                                        Surface(
                                            onClick = {
                                                if (selectedTaggedItems.none { it.id == item.id }) {
                                                    selectedTaggedItems.add(item)
                                                }
                                                draftText = replaceActiveMention(draftText, item.sku)
                                            },
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.testTag("mention_suggestion_${item.sku}"),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = item.sku,
                                                    style = MaterialTheme.typography.labelMedium.tabularMono(),
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                )
                                                Text(
                                                    text = item.name,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Bottom Composer
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // Priority dropdown selector
                            val priorityOptions = remember {
                                MessageTagPriority.entries.map { DropdownOption(it, it.label) }
                            }
                            CompactFilterDropdown(
                                prefixLabel = "Tag Priority",
                                selectedValue = selectedPriority,
                                options = priorityOptions,
                                onSelect = { selectedPriority = it },
                                isActiveFilter = selectedPriority != MessageTagPriority.NOTE,
                                testTag = "chat_priority_dropdown",
                                modifier = Modifier.fillMaxWidth(),
                            )

                            // Selected tagged items chips
                            if (selectedTaggedItems.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    selectedTaggedItems.forEach { tagged ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                            shape = RoundedCornerShape(999.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .clickable { selectedTaggedItems.removeAll { it.id == tagged.id } }
                                                    .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Text(
                                                    text = "${tagged.sku} · ${tagged.name}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Remove tagged item ${tagged.sku}",
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Tag Item button + Input + Send button
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilledTonalButton(
                                    onClick = { showTagPicker = true },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .height(44.dp)
                                        .testTag("open_tag_item_picker_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.LocalOffer,
                                        contentDescription = "Tag inventory item",
                                        modifier = Modifier.size(18.dp),
                                    )
                                    if (selectedTaggedItems.isNotEmpty()) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "${selectedTaggedItems.size}",
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = draftText,
                                    onValueChange = { if (it.length <= 1000) draftText = it },
                                    placeholder = { Text("Write team note or @SKU…") },
                                    maxLines = 3,
                                    shape = RoundedCornerShape(16.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("chat_message_input"),
                                )

                                val canSend = !isMutating &&
                                    (draftText.isNotBlank() || selectedTaggedItems.isNotEmpty())
                                FilledIconButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val msgText = draftText.trim()
                                        val tagsSnapshot = selectedTaggedItems.toList()
                                        val prioritySnapshot = selectedPriority
                                        onSendMessage(msgText, prioritySnapshot, tagsSnapshot) {
                                            draftText = ""
                                            selectedTaggedItems.clear()
                                            selectedPriority = MessageTagPriority.NOTE
                                        }
                                    },
                                    enabled = canSend,
                                    modifier = Modifier
                                        .size(50.dp)
                                        .testTag("send_chat_message_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = "Send team message",
                                    )
                                }
                            }
                        }
                    }
                }

                if (showTagPicker) {
                    TagItemPickerSheet(
                        items = model.items,
                        alreadySelectedIds = selectedTaggedItems.map { it.id }.toSet(),
                        onDismiss = { showTagPicker = false },
                        onApply = { chosen ->
                            selectedTaggedItems.clear()
                            selectedTaggedItems.addAll(chosen)
                            showTagPicker = false
                        },
                    )
                }

                deletingMessage?.let { targetMsg ->
                    AlertDialog(
                        onDismissRequest = { if (!isMutating) deletingMessage = null },
                        title = { Text("Delete this message?") },
                        text = {
                            val preview = targetMsg.text.trim().ifBlank {
                                "${targetMsg.taggedItems.size} tagged SKU(s)"
                            }
                            Text("Remove \"$preview\" from team chat for all members?")
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onDeleteMessage(targetMsg) {
                                        deletingMessage = null
                                    }
                                },
                                enabled = !isMutating,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.testTag("confirm_delete_chat_message_button"),
                            ) {
                                Text("Delete")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = { deletingMessage = null },
                                enabled = !isMutating,
                            ) {
                                Text("Cancel")
                            }
                        },
                        modifier = Modifier.testTag("delete_chat_message_dialog"),
                    )
                }
            }
        }
    }
}

@Composable
private fun TeamMessageBubble(
    message: TeamMessage,
    isMine: Boolean,
    timestampText: String,
    onTaggedItemClick: (String) -> Unit,
    onRequestDelete: (() -> Unit)? = null,
) {
    val (tagBg, tagFg) = priorityTagColors(message.tagEnum)
    val bubbleBg = if (isMine) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val bubbleBorder = if (message.tagEnum == MessageTagPriority.URGENT ||
        message.tagEnum == MessageTagPriority.SHORTAGE_ALERT ||
        message.tagEnum == MessageTagPriority.EXPIRY_WARNING
    ) {
        tagFg.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outline
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = bubbleBg,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, bubbleBorder),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(0.92f)
                .testTag("chat_message_${message.id}"),
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = if (isMine) "You (${message.senderName})" else message.senderName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (message.hasPendingWrites) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = "Queued for sync",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                    Surface(
                        color = tagBg,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = message.tagEnum.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = tagFg,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }

                if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                if (message.taggedItems.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        message.taggedItems.forEach { tagged ->
                            TaggedItemChipCard(
                                tagged = tagged,
                                onClick = { onTaggedItemClick(tagged.itemId) },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = timestampText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (isMine && onRequestDelete != null) {
                        IconButton(
                            onClick = onRequestDelete,
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("delete_chat_message_${message.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete message",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaggedItemChipCard(
    tagged: TaggedItemRef,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tagged_item_chip_${tagged.sku}"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Inventory2,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = tagged.sku,
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = tagged.itemName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Text(
                text = "Tap to inspect ›",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TagItemPickerSheet(
    items: List<InventoryItem>,
    alreadySelectedIds: Set<String>,
    onDismiss: () -> Unit,
    onApply: (List<InventoryItem>) -> Unit,
) {
    var search by remember { mutableStateOf("") }
    var draftSelectedIds by remember(alreadySelectedIds) { mutableStateOf(alreadySelectedIds) }

    var filtered by remember { mutableStateOf(items) }
    LaunchedEffect(items, search) {
        if (search.isNotEmpty()) {
            delay(300L)
        }
        filtered = withContext(Dispatchers.Default) {
            val q = search.trim().lowercase()
            if (q.isEmpty()) {
                items
            } else {
                items.filter { item ->
                    item.sku.lowercase().contains(q) ||
                        item.name.lowercase().contains(q) ||
                        item.category.lowercase().contains(q)
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("tag_item_picker_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Tag Inventory SKUs",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Sorted by SKU (${items.size} items) · Select 1 or more",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close SKU picker")
                }
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search by SKU or Item Name…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(onClick = { search = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tag_item_picker_search"),
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(
                    items = filtered,
                    key = { it.id },
                    contentType = { "picker_item" },
                ) { item ->
                    val isChecked = item.id in draftSelectedIds
                    val onToggleItem = remember(item.id, isChecked) {
                        {
                            draftSelectedIds = if (isChecked) {
                                draftSelectedIds - item.id
                            } else {
                                draftSelectedIds + item.id
                            }
                        }
                    }
                    Surface(
                        onClick = onToggleItem,
                        color = if (isChecked) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            width = if (isChecked) 1.5.dp else 1.dp,
                            color = if (isChecked) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("picker_item_${item.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = if (isChecked) {
                                    Icons.Rounded.CheckCircle
                                } else {
                                    Icons.Rounded.RadioButtonUnchecked
                                },
                                contentDescription = null,
                                tint = if (isChecked) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(8.dp),
                                    ) {
                                        Text(
                                            text = item.sku,
                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                    Text(
                                        text = "Closing: ${formatDisplayQty(item.inStockQty)} ${item.uom}",
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

            Button(
                onClick = {
                    val chosen = items.filter { it.id in draftSelectedIds }
                    onApply(chosen)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("tag_item_picker_done_button"),
            ) {
                Text("Attach ${draftSelectedIds.size} Tagged Item(s)")
            }
        }
    }
}

@Composable
private fun priorityTagColors(priority: MessageTagPriority): Pair<Color, Color> {
    val semantic = LocalErpSemanticColors.current
    return when (priority) {
        MessageTagPriority.NOTE -> semantic.infoBg to semantic.infoFg
        MessageTagPriority.SHORTAGE_ALERT -> semantic.shortBg to semantic.shortFg
        MessageTagPriority.EXPIRY_WARNING -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        MessageTagPriority.URGENT -> semantic.overageBg to semantic.overageFg
    }
}

private fun extractActiveMentionQuery(text: String): String? {
    val atIndex = text.lastIndexOf('@')
    if (atIndex < 0) return null
    if (atIndex > 0 && !text[atIndex - 1].isWhitespace()) return null
    val afterAt = text.substring(atIndex + 1)
    if (afterAt.any { it.isWhitespace() }) return null
    return afterAt
}

private fun replaceActiveMention(text: String, sku: String): String {
    val atIndex = text.lastIndexOf('@')
    if (atIndex < 0) return "$text @$sku "
    return text.substring(0, atIndex) + "@$sku "
}
