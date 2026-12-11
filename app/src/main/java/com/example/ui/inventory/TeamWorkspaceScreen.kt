package com.example.ui.inventory

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AddBusiness
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Workspace
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpDangerButton
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.rememberErpLayoutMetrics
import com.example.ui.theme.tabularMono

@Composable
fun TeamWorkspaceScreen(
    activeWorkspace: Workspace?,
    workspaces: List<Workspace>,
    currentUserId: String = "",
    userDisplayName: String,
    userEmail: String,
    isOnline: Boolean,
    isMutating: Boolean,
    onSwitchWorkspace: (Workspace) -> Unit,
    onCreateWorkspace: (String, () -> Unit) -> Unit,
    onJoinWorkspace: (String, () -> Unit) -> Unit,
    onRenameWorkspace: (String, () -> Unit) -> Unit,
    onToggleMemberBlocked: (String, Boolean) -> Unit = { _, _ -> },
    onSetAllMembersBlocked: (Boolean) -> Unit = {},
    onRemoveMember: (String, () -> Unit) -> Unit = { _, done -> done() },
    onUpdateTeamAllowedModules: (List<String>, () -> Unit) -> Unit = { _, done -> done() },
    onLeaveWorkspace: (() -> Unit) -> Unit = { done -> done() },
    onCodeCopied: (String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val semantic = LocalErpSemanticColors.current
    val layout = rememberErpLayoutMetrics()

    var showCreateDialog by remember { mutableStateOf(false) }
    var showJoinDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var memberPendingRemoval by remember { mutableStateOf<String?>(null) }
    var showLeaveConfirm by remember { mutableStateOf(false) }

    val isOwner = activeWorkspace?.isOwner(currentUserId) == true

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = layout.screenHorizontalPad,
                end = layout.screenHorizontalPad,
                top = layout.screenTopPad,
                bottom = 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(layout.elementGap),
        ) {
            if (activeWorkspace != null) {
                item(key = "active_ws_card", contentType = "active_ws") {
                    ErpCard(
                        containerColor = semantic.primaryLight,
                        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "ACTIVE WORKSPACE",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Surface(
                                            color = if (isOwner) semantic.infoBg else semantic.matchBg,
                                            shape = ErpTokens.ChipShape,
                                            border = BorderStroke(
                                                0.5.dp,
                                                (if (isOwner) semantic.infoFg else semantic.matchFg).copy(alpha = 0.35f),
                                            ),
                                        ) {
                                            Text(
                                                text = if (isOwner) "Admin" else "Team Member",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isOwner) semantic.infoFg else semantic.matchFg,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = activeWorkspace.name,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (isOwner) {
                                    IconButton(
                                        onClick = { showRenameDialog = true },
                                        modifier = Modifier.testTag("rename_workspace_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = "Rename workspace",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = ErpTokens.ButtonShape,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column {
                                        Text(
                                            text = "TEAM INVITE CODE",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = activeWorkspace.joinCode,
                                            style = MaterialTheme.typography.headlineSmall.tabularMono().copy(
                                                fontSize = 24.sp,
                                                letterSpacing = 3.sp,
                                            ),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.testTag("workspace_join_code"),
                                        )
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        IconButton(
                                            onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                clipboard.setPrimaryClip(
                                                    ClipData.newPlainText("Markhor ERP Code", activeWorkspace.joinCode),
                                                )
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onCodeCopied("Copied code ${activeWorkspace.joinCode}")
                                            },
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCopy,
                                                contentDescription = "Copy invite code",
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(
                                                        Intent.EXTRA_TEXT,
                                                        "Join our \"${activeWorkspace.name}\" inventory in Markhor ERP! Use invite code: ${activeWorkspace.joinCode}",
                                                    )
                                                }
                                                try {
                                                    context.startActivity(Intent.createChooser(sendIntent, "Share Team Code"))
                                                } catch (_: Exception) {
                                                    onCodeCopied("No app available to share code ${activeWorkspace.joinCode}")
                                                }
                                            },
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Share,
                                                contentDescription = "Share invite code",
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.People,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "${activeWorkspace.memberCount} member(s) · Share code so teammates join from their phones",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            if (!isOwner) {
                                OutlinedButton(
                                    onClick = { showLeaveConfirm = true },
                                    enabled = !isMutating,
                                    shape = ErpTokens.ButtonShape,
                                    border = BorderStroke(1.dp, semantic.overageFg.copy(alpha = 0.5f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = semantic.overageFg,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = ErpTokens.ButtonHeight)
                                        .testTag("leave_workspace_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ExitToApp,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Leave Workspace")
                                }
                            }
                        }
                    }
                }
            }

            item(key = "team_actions", contentType = "actions_row") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(layout.elementGap),
                ) {
                    ErpPrimaryButton(
                        onClick = { showJoinDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("join_team_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GroupAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Join Team")
                    }
                    ErpSecondaryButton(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("create_workspace_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddBusiness,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New Team")
                    }
                }
            }

            // Team Members & Access Control Directory
            if (activeWorkspace != null) {
                item(key = "team_directory_card", contentType = "team_directory") {
                    val sortedMembers = remember(activeWorkspace.memberUids, activeWorkspace.memberNames, activeWorkspace.ownerId) {
                        activeWorkspace.memberUids.sortedWith(
                            compareBy<String>(
                                { it != activeWorkspace.ownerId },
                                { activeWorkspace.memberDisplayName(it).lowercase() },
                            ),
                        )
                    }
                    val nonOwners = remember(activeWorkspace.memberUids, activeWorkspace.ownerId) {
                        activeWorkspace.nonOwnerMemberUids()
                    }
                    val allTeamBlocked = nonOwners.isNotEmpty() && nonOwners.all { it in activeWorkspace.blockedMemberUids }

                    ErpCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("team_directory_card"),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AdminPanelSettings,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column {
                                        Text(
                                            text = "TEAM DIRECTORY (${sortedMembers.size})",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = if (isOwner) {
                                                "Block, unblock, or remove member access"
                                            } else {
                                                "Members in ${activeWorkspace.name}"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                if (isOwner && nonOwners.isNotEmpty()) {
                                    FilledTonalButton(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onSetAllMembersBlocked(!allTeamBlocked)
                                        },
                                        enabled = !isMutating,
                                        shape = ErpTokens.ButtonShape,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = if (allTeamBlocked) semantic.matchBg else semantic.overageBg,
                                            contentColor = if (allTeamBlocked) semantic.matchFg else semantic.overageFg,
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = ErpTokens.ButtonHeight)
                                            .testTag("toggle_block_all_members_button"),
                                    ) {
                                        Icon(
                                            imageVector = if (allTeamBlocked) Icons.Rounded.LockOpen else Icons.Rounded.Block,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (allTeamBlocked) "Unblock All" else "Block All",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline,
                            )

                            sortedMembers.forEachIndexed { idx, memberUid ->
                                val memberIsOwner = activeWorkspace.isOwner(memberUid)
                                val memberBlocked = activeWorkspace.isMemberBlocked(memberUid)
                                val memberName = activeWorkspace.memberDisplayName(memberUid)
                                val isYou = memberUid == currentUserId

                                if (idx > 0) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .testTag("team_member_row_$memberUid"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = if (isYou) "$memberName (You)" else memberName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val memberIsSupervisor = activeWorkspace.isSupervisor(memberUid)
                                        val (badgeBg, badgeFg, badgeLabel) = when {
                                            memberIsOwner -> Triple(semantic.infoBg, semantic.infoFg, "Admin")
                                            memberBlocked -> Triple(semantic.overageBg, semantic.overageFg, "Blocked")
                                            memberIsSupervisor -> Triple(semantic.infoBg, semantic.infoFg, "Supervisor")
                                            else -> Triple(semantic.matchBg, semantic.matchFg, "Active")
                                        }
                                        Surface(
                                            color = badgeBg,
                                            shape = ErpTokens.ChipShape,
                                        ) {
                                            Text(
                                                text = badgeLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = badgeFg,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }

                                    if (isOwner && !memberIsOwner) {
                                        OutlinedButton(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onToggleMemberBlocked(memberUid, !memberBlocked)
                                            },
                                            enabled = !isMutating,
                                            shape = ErpTokens.ButtonShape,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = if (memberBlocked) semantic.matchFg else semantic.overageFg,
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = ErpTokens.ButtonHeight)
                                                .testTag("member_block_toggle_$memberUid"),
                                        ) {
                                            Text(
                                                text = if (memberBlocked) "Unblock" else "Block",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        IconButton(
                                            onClick = { memberPendingRemoval = memberUid },
                                            enabled = !isMutating,
                                            modifier = Modifier.testTag("member_remove_button_$memberUid"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PersonRemove,
                                                contentDescription = "Remove $memberName",
                                                tint = semantic.overageFg,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            val removedBlockedUids = remember(
                                activeWorkspace.blockedMemberUids,
                                activeWorkspace.memberUids,
                                activeWorkspace.ownerId,
                            ) {
                                activeWorkspace.blockedMemberUids.filter {
                                    it.isNotBlank() && it !in activeWorkspace.memberUids && it != activeWorkspace.ownerId
                                }
                            }
                            if (isOwner && removedBlockedUids.isNotEmpty()) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                                Text(
                                    text = "REMOVED & BLOCKED (${removedBlockedUids.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.overageFg,
                                    fontWeight = FontWeight.Bold,
                                )
                                removedBlockedUids.forEach { removedUid ->
                                    val displayLabel = activeWorkspace.memberNames[removedUid]?.takeIf { it.isNotBlank() }
                                        ?: "Removed User (${removedUid.take(6)})"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 2.dp)
                                            .testTag("removed_blocked_row_$removedUid"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = displayLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onToggleMemberBlocked(removedUid, false)
                                            },
                                            enabled = !isMutating,
                                            shape = ErpTokens.ButtonShape,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = semantic.matchFg,
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = ErpTokens.ButtonHeight)
                                                .testTag("unblock_removed_member_$removedUid"),
                                        ) {
                                            Text(
                                                text = "Unblock",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Admin-Only: Team Member App Access (Speed Mode)
                if (isOwner) {
                    item(key = "team_permissions_card", contentType = "team_permissions") {
                        val savedModules = activeWorkspace.resolvedTeamAllowedModules()
                        var draftModules by remember(activeWorkspace.id, activeWorkspace.teamAllowedModules) {
                            mutableStateOf(savedModules)
                        }
                        val hasChanges = draftModules != savedModules

                        ErpCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("team_module_permissions_card"),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "TEAM MEMBER APP ACCESS (SPEED MODE)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = "Choose which modules workers see for faster loading on mobile devices",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outline,
                                )

                                Workspace.CONFIGURABLE_TEAM_MODULES.forEach { moduleKey ->
                                    val (label, desc) = modulePermissionMeta(moduleKey)
                                    val checked = moduleKey in draftModules
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = desc,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Switch(
                                            checked = checked,
                                            enabled = !isMutating,
                                            onCheckedChange = { enabled ->
                                                draftModules = if (enabled) {
                                                    draftModules + moduleKey
                                                } else {
                                                    draftModules - moduleKey
                                                }
                                            },
                                            modifier = Modifier.testTag("module_toggle_$moduleKey"),
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TextButton(
                                        onClick = {
                                            draftModules = Workspace.DEFAULT_TEAM_ALLOWED_MODULES.toSet()
                                        },
                                        enabled = !isMutating,
                                        shape = ErpTokens.ButtonShape,
                                    ) {
                                        Text("Worker Defaults")
                                    }
                                    ErpPrimaryButton(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onUpdateTeamAllowedModules(
                                                Workspace.CONFIGURABLE_TEAM_MODULES.filter { it in draftModules },
                                            ) {}
                                        },
                                        enabled = hasChanges && !isMutating,
                                        modifier = Modifier.testTag("save_team_permissions_button"),
                                    ) {
                                        Text(if (isMutating) "Saving…" else "Save Access")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "offline_cloud_card", contentType = "info_card") {
                ErpCard(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDone,
                            contentDescription = null,
                            tint = semantic.matchFg,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (isOnline) "Cloud Sync Active" else "Offline Collaboration Active",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Inventory items, ERP closing balances, physical counts, batches, and audit snapshots are cached locally on this phone and sync automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (workspaces.size > 1) {
                item(key = "ws_list_header", contentType = "section_header") {
                    Text(
                        text = "YOUR WORKSPACES",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                items(
                    items = workspaces,
                    key = { it.id },
                    contentType = { "workspace_row" },
                ) { ws ->
                    val isSelected = ws.id == activeWorkspace?.id
                    val blockedHere = ws.isMemberBlocked(currentUserId)
                    ErpCard(
                        onClick = { onSwitchWorkspace(ws) },
                        containerColor = if (isSelected) semantic.primaryLight else MaterialTheme.colorScheme.surface,
                        borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ws.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = buildString {
                                        append("Code ${ws.joinCode} · ${ws.memberCount} member(s)")
                                        if (ws.isOwner(currentUserId)) append(" · Admin")
                                        if (blockedHere) append(" · Blocked")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (blockedHere) semantic.overageFg else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Active workspace",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "account_card", contentType = "account_card") {
                ErpCard(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = userDisplayName.ifBlank { "Google Account" },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (userEmail.isNotBlank()) {
                                Text(
                                    text = userEmail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        ErpSecondaryButton(
                            onClick = onSignOut,
                            modifier = Modifier.testTag("sign_out_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sign out")
                        }
                    }
                }
            }
        }
    }

    if (showJoinDialog) {
        var code by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!isMutating) showJoinDialog = false },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Join Team Workspace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter the 6-character invite code shown on your teammate's phone.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = code,
                        onValueChange = { input ->
                            val filtered = input.uppercase().filter { it.isLetterOrDigit() }.take(6)
                            code = filtered
                        },
                        label = { Text("Invite Code") },
                        placeholder = { Text("e.g., K7M9P2") },
                        singleLine = true,
                        shape = ErpTokens.ButtonShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("join_code_input"),
                    )
                }
            },
            confirmButton = {
                ErpPrimaryButton(
                    onClick = { onJoinWorkspace(code) { showJoinDialog = false } },
                    enabled = code.length == 6 && !isMutating,
                    modifier = Modifier.testTag("confirm_join_button"),
                ) {
                    Text(if (isMutating) "Joining…" else "Join")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showJoinDialog = false },
                    enabled = !isMutating,
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showCreateDialog) {
        var wsName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!isMutating) showCreateDialog = false },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("New Inventory Workspace") },
            text = {
                OutlinedTextField(
                    value = wsName,
                    onValueChange = { if (it.length <= 60) wsName = it },
                    label = { Text("Workspace Name") },
                    placeholder = { Text("e.g., Downtown Storefront") },
                    singleLine = true,
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_workspace_name_input"),
                )
            },
            confirmButton = {
                ErpPrimaryButton(
                    onClick = { onCreateWorkspace(wsName) { showCreateDialog = false } },
                    enabled = wsName.trim().length >= 2 && !isMutating,
                    modifier = Modifier.testTag("confirm_create_workspace_button"),
                ) {
                    Text(if (isMutating) "Creating…" else "Create")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCreateDialog = false },
                    enabled = !isMutating,
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showRenameDialog && activeWorkspace != null) {
        var newName by remember(activeWorkspace) { mutableStateOf(activeWorkspace.name) }
        AlertDialog(
            onDismissRequest = { if (!isMutating) showRenameDialog = false },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Rename Workspace") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { if (it.length <= 60) newName = it },
                    label = { Text("Workspace Name") },
                    singleLine = true,
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                ErpPrimaryButton(
                    onClick = { onRenameWorkspace(newName) { showRenameDialog = false } },
                    enabled = newName.trim().length >= 2 && !isMutating,
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRenameDialog = false },
                    enabled = !isMutating,
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    val pendingMemberUid = memberPendingRemoval
    if (pendingMemberUid != null && activeWorkspace != null) {
        val targetUid = pendingMemberUid
        val memberName = activeWorkspace.memberDisplayName(targetUid)
        AlertDialog(
            onDismissRequest = { if (!isMutating) memberPendingRemoval = null },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Remove Team Member?") },
            text = {
                Text(
                    "Remove $memberName from \"${activeWorkspace.name}\"? Their device will immediately lose access to this workspace unless re-invited.",
                )
            },
            confirmButton = {
                ErpDangerButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRemoveMember(targetUid) { memberPendingRemoval = null }
                    },
                    enabled = !isMutating,
                    modifier = Modifier.testTag("confirm_remove_member_button"),
                ) {
                    Text(if (isMutating) "Removing…" else "Remove")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { memberPendingRemoval = null },
                    enabled = !isMutating,
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showLeaveConfirm && activeWorkspace != null) {
        AlertDialog(
            onDismissRequest = { if (!isMutating) showLeaveConfirm = false },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Leave Workspace?") },
            text = {
                Text("Leave \"${activeWorkspace.name}\"? You can rejoin later using an invite code from the Admin.")
            },
            confirmButton = {
                ErpDangerButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLeaveWorkspace { showLeaveConfirm = false }
                    },
                    enabled = !isMutating,
                ) {
                    Text(if (isMutating) "Leaving…" else "Leave")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLeaveConfirm = false },
                    enabled = !isMutating,
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

private fun modulePermissionMeta(moduleKey: String): Pair<String, String> = when (moduleKey) {
    "STOCK_COUNT" -> "Physical Stock Count" to "Live counting table, carton & batch entry"
    "BATCHES" -> "Batches & Expiry" to "Lot numbers, received dates & expiry ledger"
    "TEAM_CHAT" -> "Team Chat" to "Shop-floor messaging & SKU alerts"
    "INVENTORY" -> "Inventory Master" to "Read-only catalog & full item specs"
    "COUNT_HISTORY" -> "Count History" to "Immutable audit snapshots & variance log"
    "WAREHOUSES" -> "Warehouses (Depot)" to "Warehouse directory & depot totals"
    else -> moduleKey to "Module access"
}
