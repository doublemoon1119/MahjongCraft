package com.doublemoon1119.mahjongcraft.flow.server.membership.repository

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [PlayerMembershipRepositoryImpl] 唯一歸屬與並發行為測試。 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerMembershipRepositoryImplTest {
    /** 同一玩家同時競爭多個場地時只能成功占用其中一個。 */
    @Test
    fun `test concurrent claims keep exactly one table membership`() = runTest {
        val repository = PlayerMembershipRepositoryImpl()
        val playerId = Uuid.random()
        val venueIds = List(20) { Uuid.random() }

        val results = venueIds.map { venueId -> async { venueId to repository.claim(playerId, venueId) } }.awaitAll()
        val claimedVenueId = results.single { it.second }.first

        assertEquals(claimedVenueId, repository.getVenueId(playerId))
    }

    /** 舊場地的延遲 release 不得清除玩家後來建立的新歸屬。 */
    @Test
    fun `test release only removes the matching table membership`() = runTest {
        val repository = PlayerMembershipRepositoryImpl()
        val playerId = Uuid.random()
        val oldVenueId = Uuid.random()
        val newVenueId = Uuid.random()

        assertTrue(repository.claim(playerId, oldVenueId))
        repository.release(playerId, oldVenueId)
        assertTrue(repository.claim(playerId, newVenueId))
        repository.release(playerId, oldVenueId)

        assertEquals(newVenueId, repository.getVenueId(playerId))
        repository.clearAll()
        assertNull(repository.getVenueId(playerId))
    }

    /** 來源已過期時 guarded release 不得清除後來仍存在的歸屬。 */
    @Test
    fun `guarded release preserves membership when source is stale`() = runTest {
        val repository = PlayerMembershipRepositoryImpl()
        val playerId = Uuid.random()
        val venueId = Uuid.random()
        assertTrue(repository.claim(playerId, venueId))

        assertEquals(false, repository.releaseIf(playerId, venueId) { false })
        assertEquals(venueId, repository.getVenueId(playerId))
        assertEquals(true, repository.releaseIf(playerId, venueId) { true })
        assertNull(repository.getVenueId(playerId))
    }

    /** 有條件占用只在條件成立且玩家沒有其他歸屬時占用，否則歸屬不變。 */
    @Test
    fun `guarded claim takes the venue only while the source still holds the player`() = runTest {
        val repository = PlayerMembershipRepositoryImpl()
        val playerId = Uuid.random()
        val venueId = Uuid.random()
        val otherVenueId = Uuid.random()

        assertEquals(MembershipClaimResult.STALE, repository.claimIf(playerId, venueId) { false })
        assertNull(repository.getVenueId(playerId))
        assertEquals(MembershipClaimResult.CLAIMED, repository.claimIf(playerId, venueId) { true })
        assertEquals(venueId, repository.getVenueId(playerId))
        assertEquals(MembershipClaimResult.CLAIMED, repository.claimIf(playerId, venueId) { true })
        assertEquals(MembershipClaimResult.HELD_ELSEWHERE, repository.claimIf(playerId, otherVenueId) { true })
        assertEquals(MembershipClaimResult.STALE, repository.claimIf(playerId, otherVenueId) { false })
        assertEquals(venueId, repository.getVenueId(playerId))
    }

    /** 占用期間執行的工作結束後，依條件保留或退回歸屬；已占用其他場地時不執行工作。 */
    @Test
    fun `an attempt keeps or returns its claim by its own outcome`() = runTest {
        val repository = PlayerMembershipRepositoryImpl()
        val playerId = Uuid.random()
        val venueId = Uuid.random()

        assertEquals(MembershipAttempt.Completed(1), repository.attemptWithClaim(playerId, venueId, keepClaim = { false }) { 1 })
        assertNull(repository.getVenueId(playerId))
        assertEquals(MembershipAttempt.Completed(2), repository.attemptWithClaim(playerId, venueId, keepClaim = { true }) { 2 })
        assertEquals(venueId, repository.getVenueId(playerId))
        assertEquals(
            expected = MembershipAttempt.HeldElsewhere(venueId),
            actual = repository.attemptWithClaim(playerId, Uuid.random(), keepClaim = { false }) { error("Not run") },
        )
    }

    /** 失敗或被取消的工作也會退回歸屬。 */
    @Test
    fun `a failed or cancelled attempt returns its claim`() = runTest {
        val repository = PlayerMembershipRepositoryImpl()
        val playerId = Uuid.random()
        val venueId = Uuid.random()

        assertFailsWith<IllegalStateException> { repository.attemptWithClaim(playerId, venueId, keepClaim = { false }) { error("Failed") } }
        assertNull(repository.getVenueId(playerId))
        val pending = launch { repository.attemptWithClaim(playerId, venueId, keepClaim = { false }) { awaitCancellation() } }
        runCurrent()
        assertEquals(venueId, repository.getVenueId(playerId))
        pending.cancelAndJoin()
        assertNull(repository.getVenueId(playerId))
    }

    /** 工作進行中的釋放交給工作決定；同一場地有多個工作時，最後結束的工作才退回歸屬。 */
    @Test
    fun `a claim held by pending attempts is returned only by the last one`() = runTest {
        val repository = PlayerMembershipRepositoryImpl()
        val playerId = Uuid.random()
        val venueId = Uuid.random()
        val firstGate = CompletableDeferred<Unit>()
        val secondGate = CompletableDeferred<Unit>()
        val first = launch { repository.attemptWithClaim(playerId, venueId, keepClaim = { false }) { firstGate.await() } }
        val second = launch { repository.attemptWithClaim(playerId, venueId, keepClaim = { false }) { secondGate.await() } }
        runCurrent()

        assertEquals(true, repository.releaseIf(playerId, venueId) { true })
        assertEquals(venueId, repository.getVenueId(playerId))
        firstGate.complete(Unit)
        first.join()
        assertEquals(venueId, repository.getVenueId(playerId))
        secondGate.complete(Unit)
        second.join()
        assertNull(repository.getVenueId(playerId))
        repository.claim(playerId, venueId)
        assertEquals(true, repository.releaseIf(playerId, venueId) { true })
        assertNull(repository.getVenueId(playerId))
    }

    /** 完整替換歸屬時應移除舊 session 的索引並載入新索引。 */
    @Test
    fun `test replace all swaps the complete membership index`() = runTest {
        val repository = PlayerMembershipRepositoryImpl()
        val oldPlayerId = Uuid.random()
        val newPlayerId = Uuid.random()
        val newVenueId = Uuid.random()
        repository.claim(oldPlayerId, Uuid.random())

        repository.replaceAll(mapOf(newPlayerId to newVenueId))

        assertNull(repository.getVenueId(oldPlayerId))
        assertEquals(newVenueId, repository.getVenueId(newPlayerId))
    }
}
