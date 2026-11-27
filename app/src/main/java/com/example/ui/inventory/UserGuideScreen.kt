package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AssignmentTurnedIn
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AbcPriorityClass
import com.example.ui.theme.AmberShortage
import com.example.ui.theme.AmberShortageSoft
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonSoft
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.SlateCobalt
import com.example.ui.theme.SlateMist

private data class GuideTopic(
    val stepNumber: Int,
    val badge: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accentBg: Color,
    val accentFg: Color,
    val exampleBox: String,
    val steps: List<String>,
)

@Composable
fun UserGuideScreen(
    onOpenStockCount: () -> Unit = {},
    onOpenTeamChat: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val horizontalPad = if (isCompact) 12.dp else 16.dp

    val topics = listOf(
        GuideTopic(
            stepNumber = 1,
            badge = "ACCESS SYNC",
            title = "ERP Closing Balance vs. Physical Count",
            subtitle = "Understand what comes from MS Access and what you count on mobile",
            icon = Icons.Rounded.Inventory2,
            accentBg = SlateMist,
            accentFg = SlateCobalt,
            exampleBox = "Example: ERP Bal = 1,000 pcs · Physical Count = 995 pcs → -5 Short",
            steps = listOf(
                "MS Access (sync.py) automatically updates SKU codes, item names, specifications, units, and ERP Closing Balances.",
                "Warehouse staff never overwrite the Access ERP Closing Balance on mobile—you only record the actual Physical Count found on the shelf.",
                "Saving a count calculates Short (-), Extra (+), or Match (0) variance and logs an uneditable Count History record.",
            ),
        ),
        GuideTopic(
            stepNumber = 2,
            badge = "MULTIPLIER",
            title = "Carton, Bag, Drum & Bundle Calculator",
            subtitle = "Count sealed packages quickly without doing mental math",
            icon = Icons.Rounded.Calculate,
            accentBg = EmeraldSoft,
            accentFg = EmeraldSync,
            exampleBox = "Formula: (Qty per Pkg × No. of Pkgs) + Loose = Total\n300 pcs/Ctn × 2 Ctns + 15 Loose = 615 pcs",
            steps = listOf(
                "Pick the package unit (Ctn, Bag, Drum, Bundle, Box, Roll, Pallet, or Pcs).",
                "Qty per Pkg auto-fills from the item's Access package size (QtyOfPkg), and you can adjust it up to 3 decimal places (e.g., 25.5 kg/drum).",
                "Enter No. of Pkgs and any Loose Qty for opened boxes. The exact total and package breakdown save automatically to Count History and CSV.",
            ),
        ),
        GuideTopic(
            stepNumber = 3,
            badge = "BATCH & ZONE",
            title = "Batch/Lot & Location-Wise Counting",
            subtitle = "Track stock across multiple racks, depots, and expiry dates",
            icon = Icons.Rounded.Science,
            accentBg = AmberShortageSoft,
            accentFg = AmberShortage,
            exampleBox = "Example: Rack A1 (400 pcs) + Rack B2 (200 pcs) → Auto-sum = 600 pcs",
            steps = listOf(
                "Switch to Batch / Lot Mode when counting raw materials or chemicals with lot numbers, manufacture dates, or expiry dates (or Received Date when no expiry exists).",
                "Switch to Location Mode to record separate quantities in each bin, rack, or warehouse—the app sums all locations into the SKU total.",
                "Tap any color segment on the Dashboard Batch Expiry bar (Expired, ≤30d Soon, Valid) to filter urgent lots immediately.",
            ),
        ),
        GuideTopic(
            stepNumber = 4,
            badge = "QUARANTINE",
            title = "Good Usable vs. Damaged / Hold Stock",
            subtitle = "Separate salable stock from leaked, torn, or expired units",
            icon = Icons.Rounded.WarningAmber,
            accentBg = CrimsonSoft,
            accentFg = CrimsonAlert,
            exampleBox = "Example: Total Counted = 100 pcs → 92 Good Usable + 8 Damaged / Quarantine",
            steps = listOf(
                "Inside the Count Stock sheet, enable the Good vs. Damaged Split section whenever you find damaged bags, leaking drums, or expired stock.",
                "Enter the Damaged / Quarantine quantity (or type Good and Damaged separately).",
                "Both Good and Damaged columns export cleanly in CSV so desktop Access and supervisors know usable on-hand stock separately.",
            ),
        ),
        GuideTopic(
            stepNumber = 5,
            badge = "AUDIT CONTROLS",
            title = "Count Sessions, Blind Mode & ABC Priority",
            subtitle = "Structured stocktakes with cycle-count frequency classes",
            icon = Icons.Rounded.AssignmentTurnedIn,
            accentBg = MaterialTheme.colorScheme.primaryContainer,
            accentFg = MaterialTheme.colorScheme.primary,
            exampleBox = "ABC Cadence: Class A = Weekly · Class B = Monthly · Class C = Quarterly",
            steps = listOf(
                "Supervisors can start a New Count Session (with optional Warehouse, Category, or ABC Class scope) to reset pending statuses to 0% while keeping all past Count History.",
                "Lock / Finalize a session once audit sign-off is complete so counts cannot be accidentally changed.",
                "Turn on Blind Count Mode in Settings to hide ERP Closing Balances until a worker submits their count. Tag SKUs A/B/C in Inventory Master or Item Details.",
            ),
        ),
        GuideTopic(
            stepNumber = 6,
            badge = "OFFLINE & TEAM",
            title = "Offline Queue & Team Chat (@ Tagging)",
            subtitle = "Zero lost counts in Wi-Fi dead zones + instant SKU discussions",
            icon = Icons.Rounded.CloudOff,
            accentBg = SlateMist,
            accentFg = SlateCobalt,
            exampleBox = "In Team Chat: type @AER00001 or tap \"Tag SKU\" to attach live stock & count snapshot",
            steps = listOf(
                "Watch the status banner under the top bar: Green means all synced; Blue shows uploads in progress; Amber/Red shows how many counts are safely queued on your phone offline.",
                "Counts entered without signal automatically upload as soon as internet returns. If any uploads are still pending, the app warns you before signing out.",
                "Use Team Chat to tag specific SKUs with Priority labels (Shortage Alert, Expiry Warning, Urgent)—tapping any tagged SKU badge opens its Item Details.",
            ),
        ),
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("user_guide_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = 6.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 10.dp),
        ) {
            item(key = "guide_intro", contentType = "guide_intro") {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .size(20.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "HOW TO USE MARKHOR ERP",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "Warehouse Quick-Start Guide",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Text(
                            text = "Plain-language reference for physical stock counts, carton multipliers, batch expiry tracking, ABC cycle counts, and offline-safe syncing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AbcPriorityBadge(abcClass = AbcPriorityClass.A, showFullLabel = true)
                            AbcPriorityBadge(abcClass = AbcPriorityClass.B, showFullLabel = true)
                        }
                        AbcPriorityBadge(abcClass = AbcPriorityClass.C, showFullLabel = true)
                    }
                }
            }

            itemsIndexed(
                items = topics,
                key = { _, topic -> topic.stepNumber },
                contentType = { _, _ -> "guide_topic" },
            ) { _, topic ->
                GuideTopicCard(topic = topic)
            }

            item(key = "guide_quick_actions", contentType = "guide_actions") {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Ready to start counting?",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onOpenStockCount,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("guide_open_count_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Go to Count")
                            }
                            Button(
                                onClick = onOpenTeamChat,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .testTag("guide_open_chat_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Forum,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Team Chat")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideTopicCard(topic: GuideTopic) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("user_guide_topic_${topic.stepNumber}"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = topic.accentBg,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(
                        imageVector = topic.icon,
                        contentDescription = null,
                        tint = topic.accentFg,
                        modifier = Modifier
                            .padding(9.dp)
                            .size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Surface(
                        color = topic.accentBg.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = "STEP ${topic.stepNumber} · ${topic.badge}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = topic.accentFg,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = topic.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = topic.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                topic.steps.forEachIndexed { idx, line ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = topic.exampleBox,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }
    }
}

private data class ContextualTipContent(
    val title: String,
    val icon: ImageVector,
    val tips: List<String>,
)

@Composable
fun ContextualHelpDialog(
    destination: AppDestination,
    onDismiss: () -> Unit,
    onOpenFullGuide: () -> Unit,
) {
    val content = when (destination) {
        AppDestination.STOCK_COUNT -> ContextualTipContent(
            title = "Stock Count Quick Help",
            icon = Icons.AutoMirrored.Rounded.FactCheck,
            tips = listOf(
                "Tap any row to open Full Item Details, or tap the checkmark icon on the right to enter a count right away.",
                "Use the Package Multiplier (Qty per Pkg × Pkgs + Loose) across Normal, Batch/Lot, and Location modes.",
                "Separate Damaged / Expired Hold units inside the count sheet so usable stock stays clear.",
                "Filter by ABC Class (A Weekly, B Monthly, C Quarterly) using the Filter sheet.",
            ),
        )
        AppDestination.BATCHES -> ContextualTipContent(
            title = "Batches & Expiry Quick Help",
            icon = Icons.Rounded.Science,
            tips = listOf(
                "Group and inspect stock lots by Expiry Date (or Received Date for materials without an expiry date).",
                "Red = Expired, Amber = Expiring within 30 days, Green = Valid, Gray = No Expiry / By Received Date.",
                "Lots added during Batch Counting automatically sum into the SKU's Physical Count and save a Count History snapshot.",
            ),
        )
        AppDestination.COUNT_HISTORY -> ContextualTipContent(
            title = "Count History Quick Help",
            icon = Icons.Rounded.History,
            tips = listOf(
                "Every saved stock count records an immutable snapshot of ERP Closing vs. Physical Count, Good/Damaged split, and package breakdown.",
                "Use the Search bar or Filter sheet to narrow by Date, Warehouse, Category, Staff Member, or Short/Extra/Match variance.",
                "Tap Export CSV to download only the currently filtered audit rows with UTF-8 Excel support.",
            ),
        )
        AppDestination.TEAM_CHAT -> ContextualTipContent(
            title = "Team Chat & @ Tagging Help",
            icon = Icons.Rounded.Forum,
            tips = listOf(
                "Type @ followed by a SKU or item name (e.g., @AER00001) or tap Tag SKU to attach live ERP and Count figures to your message.",
                "Choose a Priority tag (Note, Shortage Alert, Expiry Warning, Urgent) so warehouse leads spot critical issues fast.",
                "Tap any tagged SKU chip inside a message to jump straight to that item's full details.",
            ),
        )
        AppDestination.ITEM_SETUP -> ContextualTipContent(
            title = "Warehouse & ABC Setup Help",
            icon = Icons.Rounded.Tune,
            tips = listOf(
                "Switch between Single Item Setup and Bulk Multi-Item Setup using the Mode dropdown.",
                "Assign any SKU or batch of SKUs to a Warehouse / Depot or ABC Cycle Priority (A Weekly, B Monthly, C Quarterly).",
                "All assignments stay preserved across desktop MS Access stock syncs.",
            ),
        )
        else -> ContextualTipContent(
            title = "${destination.title} Quick Help",
            icon = Icons.AutoMirrored.Rounded.HelpOutline,
            tips = listOf(
                "Open the full User Guide from the sidebar or Settings anytime for step-by-step warehouse workflows.",
            ),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = content.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text(content.title) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                content.tips.forEachIndexed { idx, tip ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = "${idx + 1}.",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = tip,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onOpenFullGuide()
                },
                modifier = Modifier.testTag("context_help_open_full_guide"),
            ) {
                Text("Open Full Guide")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("context_help_close_button"),
            ) {
                Text("Got it")
            }
        },
    )
}
