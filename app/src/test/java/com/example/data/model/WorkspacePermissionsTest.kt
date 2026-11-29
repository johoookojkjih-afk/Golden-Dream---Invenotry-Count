package com.example.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspacePermissionsTest {

    private fun sampleWorkspace(
        ownerId: String = "owner-uid-12345",
        memberUids: List<String> = listOf("owner-uid-12345", "member-uid-abcde", "member-uid-xyz99"),
        memberNames: Map<String, String> = mapOf(
            "owner-uid-12345" to "Bilal Admin",
            "member-uid-abcde" to "Ali Counter",
        ),
        blockedMemberUids: List<String> = emptyList(),
        teamAllowedModules: List<String>? = null,
    ): Workspace = Workspace(
        id = "ws-1",
        name = "Markhor Main Depot",
        ownerId = ownerId,
        joinCode = "MRK123",
        memberUids = memberUids,
        memberNames = memberNames,
        blockedMemberUids = blockedMemberUids,
        teamAllowedModules = teamAllowedModules,
        memberCount = memberUids.size.toLong(),
    )

    @Test
    fun isOwner_matchesOnlyNonBlankOwnerId() {
        val ws = sampleWorkspace()
        assertTrue(ws.isOwner("owner-uid-12345"))
        assertFalse(ws.isOwner("member-uid-abcde"))
        assertFalse(ws.isOwner(""))
        assertFalse(ws.isOwner("   "))
    }

    @Test
    fun isMemberBlocked_neverBlocksOwnerOrBlankUid() {
        val ws = sampleWorkspace(
            blockedMemberUids = listOf("owner-uid-12345", "member-uid-abcde", ""),
        )
        assertFalse(ws.isMemberBlocked("owner-uid-12345"))
        assertFalse(ws.isMemberBlocked(""))
        assertFalse(ws.isMemberBlocked("   "))
        assertTrue(ws.isMemberBlocked("member-uid-abcde"))
        assertFalse(ws.isMemberBlocked("member-uid-xyz99"))
    }

    @Test
    fun resolvedTeamAllowedModules_usesDefaultsWhenNullAndFiltersUnknownValues() {
        val defaultWs = sampleWorkspace(teamAllowedModules = null)
        assertEquals(
            setOf("STOCK_COUNT", "BATCHES", "TEAM_CHAT"),
            defaultWs.resolvedTeamAllowedModules(),
        )

        val customWs = sampleWorkspace(
            teamAllowedModules = listOf("STOCK_COUNT", "INVENTORY", "UNKNOWN_MODULE", "DASHBOARD"),
        )
        assertEquals(
            setOf("STOCK_COUNT", "INVENTORY"),
            customWs.resolvedTeamAllowedModules(),
        )

        val emptyWs = sampleWorkspace(teamAllowedModules = emptyList())
        assertEquals(emptySet<String>(), emptyWs.resolvedTeamAllowedModules())
    }

    @Test
    fun isDestinationAllowed_enforcesOwnerBlockedAndAllowedModules() {
        val ws = sampleWorkspace(
            blockedMemberUids = listOf("member-uid-xyz99"),
            teamAllowedModules = listOf("STOCK_COUNT", "INVENTORY"),
        )

        // Blank UID is always denied
        assertFalse(ws.isDestinationAllowed("", "STOCK_COUNT"))
        assertFalse(ws.isDestinationAllowed("   ", "TEAM"))

        // Blocked member is denied everywhere, including utility destinations
        assertFalse(ws.isDestinationAllowed("member-uid-xyz99", "STOCK_COUNT"))
        assertFalse(ws.isDestinationAllowed("member-uid-xyz99", "TEAM"))
        assertFalse(ws.isDestinationAllowed("member-uid-xyz99", "SETTINGS"))

        // Owner is allowed everywhere
        assertTrue(ws.isDestinationAllowed("owner-uid-12345", "DASHBOARD"))
        assertTrue(ws.isDestinationAllowed("owner-uid-12345", "STOCK_COUNT"))
        assertTrue(ws.isDestinationAllowed("owner-uid-12345", "WAREHOUSES"))

        // Active non-owner member can access allowed modules + always-allowed utility destinations
        assertTrue(ws.isDestinationAllowed("member-uid-abcde", "STOCK_COUNT"))
        assertTrue(ws.isDestinationAllowed("member-uid-abcde", "INVENTORY"))
        assertTrue(ws.isDestinationAllowed("member-uid-abcde", "TEAM"))
        assertTrue(ws.isDestinationAllowed("member-uid-abcde", "SETTINGS"))
        assertTrue(ws.isDestinationAllowed("member-uid-abcde", "USER_GUIDE"))

        // Active non-owner member cannot access disabled modules or dashboard
        assertFalse(ws.isDestinationAllowed("member-uid-abcde", "BATCHES"))
        assertFalse(ws.isDestinationAllowed("member-uid-abcde", "COUNT_HISTORY"))
        assertFalse(ws.isDestinationAllowed("member-uid-abcde", "DASHBOARD"))
    }

    @Test
    fun memberDisplayName_trimsStoredNameAndFallsBackWithRolePrefix() {
        val ws = sampleWorkspace(
            memberNames = mapOf(
                "owner-uid-12345" to "  Bilal Admin  ",
                "member-uid-abcde" to "   ",
            ),
        )
        assertEquals("Bilal Admin", ws.memberDisplayName("owner-uid-12345"))
        assertEquals("Member (member)", ws.memberDisplayName("member-uid-abcde"))
        assertEquals("Member (guest9)", ws.memberDisplayName("guest999"))

        val ownerFallbackWs = sampleWorkspace(memberNames = emptyMap())
        assertEquals("Admin (owner-)", ownerFallbackWs.memberDisplayName("owner-uid-12345"))
    }

    @Test
    fun nonOwnerMemberUids_excludesOwnerAndBlankEntries() {
        val ws = sampleWorkspace(
            memberUids = listOf("", "owner-uid-12345", "member-uid-abcde", "  ", "member-uid-xyz99"),
        )
        assertEquals(
            listOf("member-uid-abcde", "member-uid-xyz99"),
            ws.nonOwnerMemberUids(),
        )
    }
}
