package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.playerDecisionIdentity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

/** [ManagedEntityOwnership] 判斷擁有者是否仍是場地目前擁有者的測試。 */
class ManagedEntityOwnershipTest {
    /** 場地目前的對局就是 entity 所屬的場次時保留。 */
    @Test
    fun `test entity of the current match stays`() {
        val game = ManagedOwnershipFixtures.game()

        assertEquals(ManagedOwnership.CURRENT, ManagedEntityOwnership.ofMatch(game.id, game.matchId, ManagedOwnershipFixtures.snapshot(game)))
    }

    /** 場地換成別場時，舊場的 entity 移除。 */
    @Test
    fun `test entity of a replaced match goes`() {
        val game = ManagedOwnershipFixtures.game()

        assertEquals(ManagedOwnership.GONE, ManagedEntityOwnership.ofMatch(game.id, Uuid.random(), ManagedOwnershipFixtures.snapshot(game)))
    }

    /** 場地沒有對局時移除。 */
    @Test
    fun `test entity goes when the venue has no game`() {
        assertEquals(ManagedOwnership.GONE, ManagedEntityOwnership.ofMatch(Uuid.random(), Uuid.random(), ManagedOwnershipFixtures.snapshot()))
    }

    /** 未指派場地或場次的 entity 視為擁有者不在。 */
    @Test
    fun `test unassigned entity goes`() {
        val game = ManagedOwnershipFixtures.game()
        val snapshot = ManagedOwnershipFixtures.snapshot(game)

        assertEquals(ManagedOwnership.GONE, ManagedEntityOwnership.ofMatch(null, game.matchId, snapshot))
        assertEquals(ManagedOwnership.GONE, ManagedEntityOwnership.ofMatch(game.id, null, snapshot))
    }

    /** 屬於玩家某個決策的 entity 只在那位玩家目前的決策仍是它時保留，例如玩家的選擇已送出（包含逾時代為選擇）之後就移除。 */
    @Test
    fun `test entity of a player decision follows the decision`() {
        val base = ManagedOwnershipFixtures.game()
        val playerId = base.tableState.players.first().id
        val step = RuleDecisionStep(
            stepId = "mahjongcraft:test_step",
            stepIndex = 0,
            inputSpecsByPlayerId = mapOf(playerId to RuleDecisionInputSpec.Confirmation),
        )
        val window = PendingRuleDecision(id = Uuid.random(), timing = RuleDecisionTiming.entries.first(), step = step)
        val game = base.copy(pendingRuleDecision = window)
        val decision = assertNotNull(game.playerDecisionIdentity(playerId, PlayerActionContextResolver()))
        val snapshot = ManagedOwnershipFixtures.snapshot(game)

        assertEquals(ManagedOwnership.CURRENT, ManagedEntityOwnership.ofPlayerDecision(game.id, game.matchId, playerId, decision, snapshot))
        val submitted = window.copy(submissionsByPlayerId = mapOf(playerId to RuleDecisionSubmission.Confirmed))
        val advanced = ManagedOwnershipFixtures.snapshot(game.copy(pendingRuleDecision = submitted))
        assertEquals(ManagedOwnership.GONE, ManagedEntityOwnership.ofPlayerDecision(game.id, game.matchId, playerId, decision, advanced))
        assertEquals(ManagedOwnership.GONE, ManagedEntityOwnership.ofPlayerDecision(game.id, Uuid.random(), playerId, decision, snapshot))
        assertEquals(ManagedOwnership.GONE, ManagedEntityOwnership.ofPlayerDecision(game.id, game.matchId, playerId, decision = null, snapshot = snapshot))
        assertEquals(ManagedOwnership.UNKNOWN, ManagedEntityOwnership.ofPlayerDecision(game.id, game.matchId, playerId, decision, snapshot = null))
    }

    /** 權威資料無法讀取時無法判斷，保留。 */
    @Test
    fun `test entity is unknown while authority is unavailable`() {
        assertEquals(ManagedOwnership.UNKNOWN, ManagedEntityOwnership.ofMatch(Uuid.random(), Uuid.random(), null))
        assertEquals(ManagedOwnership.UNKNOWN, ManagedEntityOwnership.ofRoom(Uuid.random(), null))
    }

    /** 等待室資訊在房間存在時保留，房間不在（例如已開局）時移除。 */
    @Test
    fun `test lobby info follows the room`() {
        val room = ManagedOwnershipFixtures.room()

        assertEquals(ManagedOwnership.CURRENT, ManagedEntityOwnership.ofRoom(room.id, ManagedOwnershipFixtures.snapshot(room = room)))
        assertEquals(ManagedOwnership.GONE, ManagedEntityOwnership.ofRoom(room.id, ManagedOwnershipFixtures.snapshot()))
        assertEquals(ManagedOwnership.GONE, ManagedEntityOwnership.ofRoom(null, ManagedOwnershipFixtures.snapshot(room = room)))
    }

    /** 請求場次的查詢留下這一場的 entity，移除同一張桌子已換掉的場次與未指派場次的 entity。 */
    @Test
    fun `test match scope retires entities of a replaced match`() {
        val game = ManagedOwnershipFixtures.game()
        val current = Owned("current", game.matchId)
        val replaced = Owned("replaced", Uuid.random())
        val unassigned = Owned("unassigned", null)

        val scoped = ManagedEntityOwnership.scopeToMatch(listOf(current, replaced, unassigned), game.id, game.matchId, Owned::matchId) {
            ManagedOwnershipFixtures.snapshot(game)
        }

        assertEquals(MatchScopedEntities(requested = listOf(current), retired = listOf(replaced, unassigned)), scoped)
    }

    /** 請求的場次不是場地目前的場次時，場地目前那一場的 entity 不動。 */
    @Test
    fun `test match scope keeps entities of the current match when another match is requested`() {
        val game = ManagedOwnershipFixtures.game()
        val requestedMatch = Uuid.random()
        val requested = Owned("requested", requestedMatch)
        val current = Owned("current", game.matchId)

        val scoped = ManagedEntityOwnership.scopeToMatch(listOf(requested, current), game.id, requestedMatch, Owned::matchId) {
            ManagedOwnershipFixtures.snapshot(game)
        }

        assertEquals(MatchScopedEntities(requested = listOf(requested), retired = emptyList()), scoped)
    }

    /** 權威資料無法讀取時，別場 entity 都不移除。 */
    @Test
    fun `test match scope retires nothing while authority is unavailable`() {
        val matchId = Uuid.random()
        val requested = Owned("requested", matchId)
        val other = Owned("other", Uuid.random())

        val scoped = ManagedEntityOwnership.scopeToMatch(listOf(requested, other), Uuid.random(), matchId, Owned::matchId) { null }

        assertEquals(MatchScopedEntities(requested = listOf(requested), retired = emptyList()), scoped)
    }

    /** 只有這一場的 entity 時不讀權威狀態。 */
    @Test
    fun `test match scope reads authority only for entities of other matches`() {
        val matchId = Uuid.random()
        val requested = Owned("requested", matchId)

        val scoped = ManagedEntityOwnership.scopeToMatch(listOf(requested), Uuid.random(), matchId, Owned::matchId) {
            error("Authority must not be read")
        }

        assertEquals(MatchScopedEntities(requested = listOf(requested), retired = emptyList()), scoped)
    }

    /**
     * 測試用的受管理 entity。
     *
     * @property name 用於失敗訊息的名稱。
     * @property matchId 所屬場次。
     */
    private data class Owned(val name: String, val matchId: Uuid?)
}
