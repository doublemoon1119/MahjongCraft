package com.doublemoon1119.mahjongcraft.flow.server.membership.repository

import com.doublemoon1119.mahjongcraft.flow.server.state.venue.RawAuthoritativeWrite
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

/** 以互斥鎖保護玩家唯一場地歸屬的記憶體實作。 */
class PlayerMembershipRepositoryImpl : PlayerMembershipRepository {
    private val venueIdsByPlayerId = mutableMapOf<Uuid, Uuid>()

    /** 各玩家與場地進行中的 [attemptWithClaim] 工作數量。清除與替換歸屬時保留，讓進行中的工作照常結束。 */
    private val attemptCounts = mutableMapOf<Pair<Uuid, Uuid>, Int>()
    private val mutex = Mutex()

    @RawAuthoritativeWrite
    override suspend fun claim(playerId: Uuid, venueId: Uuid): Boolean = mutex.withLock { claimLocked(playerId, venueId) }

    @RawAuthoritativeWrite
    override suspend fun <T> attemptWithClaim(
        playerId: Uuid,
        venueId: Uuid,
        keepClaim: () -> Boolean,
        attempt: suspend () -> T,
    ): MembershipAttempt<T> {
        val key = playerId to venueId
        val heldVenueId = mutex.withLock {
            if (claimLocked(playerId, venueId)) {
                attemptCounts[key] = (attemptCounts[key] ?: 0) + 1
                null
            } else {
                venueIdsByPlayerId.getValue(playerId)
            }
        }
        if (heldVenueId != null) return MembershipAttempt.HeldElsewhere(heldVenueId)
        try {
            return MembershipAttempt.Completed(attempt())
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    val remaining = attemptCounts.getValue(key) - 1
                    if (remaining > 0) {
                        attemptCounts[key] = remaining
                    } else {
                        attemptCounts.remove(key)
                        if (venueIdsByPlayerId[playerId] == venueId && !keepClaim()) venueIdsByPlayerId.remove(playerId)
                    }
                }
            }
        }
    }

    @RawAuthoritativeWrite
    override suspend fun claimIf(
        playerId: Uuid,
        venueId: Uuid,
        isStillValid: () -> Boolean,
    ): MembershipClaimResult = mutex.withLock {
        when {
            !isStillValid() -> MembershipClaimResult.STALE
            !claimLocked(playerId, venueId) -> MembershipClaimResult.HELD_ELSEWHERE
            else -> MembershipClaimResult.CLAIMED
        }
    }

    override suspend fun getVenueId(playerId: Uuid): Uuid? = mutex.withLock { venueIdsByPlayerId[playerId] }

    @RawAuthoritativeWrite
    override suspend fun release(playerId: Uuid, venueId: Uuid) = mutex.withLock {
        if (venueIdsByPlayerId[playerId] == venueId) venueIdsByPlayerId.remove(playerId)
        Unit
    }

    @RawAuthoritativeWrite
    override suspend fun releaseIf(
        playerId: Uuid,
        venueId: Uuid,
        isStillValid: () -> Boolean,
    ): Boolean = mutex.withLock {
        if (!isStillValid()) return@withLock false
        if (venueIdsByPlayerId[playerId] == venueId && (playerId to venueId) !in attemptCounts) venueIdsByPlayerId.remove(playerId)
        true
    }

    @RawAuthoritativeWrite
    override suspend fun replaceAll(venueIdsByPlayerId: Map<Uuid, Uuid>) = mutex.withLock {
        this.venueIdsByPlayerId.clear()
        this.venueIdsByPlayerId.putAll(venueIdsByPlayerId)
    }

    @RawAuthoritativeWrite
    override suspend fun clearAll() = mutex.withLock { venueIdsByPlayerId.clear() }

    /** 在已持有互斥鎖時讓玩家占用場地。已占用其他場地時回傳 false 且不修改資料。 */
    private fun claimLocked(playerId: Uuid, venueId: Uuid): Boolean {
        val existingVenueId = venueIdsByPlayerId[playerId]
        if (existingVenueId != null && existingVenueId != venueId) return false
        venueIdsByPlayerId[playerId] = venueId
        return true
    }
}
