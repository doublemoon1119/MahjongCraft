package com.doublemoon1119.mahjongcraft.flow.server.membership.repository

import com.doublemoon1119.mahjongcraft.flow.server.state.venue.RawAuthoritativeWrite
import kotlin.uuid.Uuid

/** 伺服器內玩家與場地唯一歸屬關係的權威存取介面。 */
interface PlayerMembershipRepository {
    /**
     * 嘗試讓玩家原子占用指定場地。
     *
     * @return 成功占用或原本已占用同一場地時為 true。已占用其他場地時為 false。
     */
    @RawAuthoritativeWrite
    suspend fun claim(playerId: Uuid, venueId: Uuid): Boolean

    /**
     * 讓玩家占用指定場地，並在占用期間執行 [attempt]，例如加入或建立房間。
     *
     * - 已占用其他場地時不執行 [attempt]。
     * - 同一玩家對同一場地可以同時有多個進行中的工作。只要還有一個在進行，[releaseIf] 不會移除這個歸屬。
     * - 每個工作結束後（包含失敗與取消）在互斥鎖內檢查：已沒有進行中的工作且 [keepClaim] 不成立時釋放歸屬。
     * - [keepClaim] 只能讀取已發布資料，不得阻塞、重新呼叫此 repository 或修改來源。
     *
     * @param playerId 玩家識別碼。
     * @param venueId 要占用的場地識別碼。
     * @param keepClaim 工作結束後確認玩家已在這個場地的條件。
     * @param attempt 占用期間執行的工作。
     * @return 已占用其他場地時為 [MembershipAttempt.HeldElsewhere]，否則為工作的結果。
     */
    @RawAuthoritativeWrite
    suspend fun <T> attemptWithClaim(
        playerId: Uuid,
        venueId: Uuid,
        keepClaim: () -> Boolean,
        attempt: suspend () -> T,
    ): MembershipAttempt<T>

    /**
     * 在 repository 互斥鎖內確認來源仍有效後讓玩家占用指定場地。
     *
     * 條件只能讀取已發布資料，不得阻塞、重新呼叫此 repository 或修改來源。
     *
     * @param playerId 玩家識別碼。
     * @param venueId 要占用的場地識別碼。
     * @param isStillValid 鎖內占用前確認玩家仍屬於這個場地的條件。
     * @return 占用的結果。條件不成立時為 [MembershipClaimResult.STALE]，即使玩家已占用其他場地也一樣。
     *   不是 [MembershipClaimResult.CLAIMED] 時不修改資料。
     */
    @RawAuthoritativeWrite
    suspend fun claimIf(
        playerId: Uuid,
        venueId: Uuid,
        isStillValid: () -> Boolean,
    ): MembershipClaimResult

    /** 取得玩家目前占用的場地識別碼。尚未參與遊戲時為 null。 */
    suspend fun getVenueId(playerId: Uuid): Uuid?

    /** 僅在玩家仍占用指定桌時釋放歸屬，避免舊流程誤刪新的歸屬。 */
    @RawAuthoritativeWrite
    suspend fun release(playerId: Uuid, venueId: Uuid)

    /**
     * 在 repository 互斥鎖內確認來源仍有效後釋放玩家歸屬。
     *
     * - 條件只能讀取已發布資料，不得阻塞、重新呼叫此 repository 或修改來源。
     * - 這個場地還有 [attemptWithClaim] 的工作在進行時不移除歸屬，改由最後結束的工作決定是否釋放。
     *
     * @param playerId 玩家識別碼。
     * @param venueId 要釋放的場地識別碼。
     * @param isStillValid 鎖內刪除前確認來源仍屬於這次工作的條件。
     * @return 條件成立時為 true，包含交給進行中工作決定的情況。條件不成立時不修改資料並回傳 false。
     */
    @RawAuthoritativeWrite
    suspend fun releaseIf(
        playerId: Uuid,
        venueId: Uuid,
        isStillValid: () -> Boolean,
    ): Boolean

    /** 以已驗證的完整內容取代目前 server session 的所有玩家歸屬。 */
    @RawAuthoritativeWrite
    suspend fun replaceAll(venueIdsByPlayerId: Map<Uuid, Uuid>)

    /** 清除目前 server session 的所有玩家歸屬。 */
    @RawAuthoritativeWrite
    suspend fun clearAll()
}
