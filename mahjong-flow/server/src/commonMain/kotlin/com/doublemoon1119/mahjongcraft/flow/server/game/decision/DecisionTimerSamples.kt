package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import kotlin.uuid.Uuid

/**
 * 決策計時管理器發布的計時樣本。
 *
 * 比較一個場地的計時是否改變時，以 [keyOf] 比較：
 *
 * - 有計時器的場地，清除世代與場地版本都相同代表期間沒有任何交接。版本在同一個清除世代內不重複使用。
 * - 沒有計時器、但仍有對局的場地以 [removedVersions] 記下的版本為版本。場地的計時器每次被移除都分配新版本，其他場地的移除
 *   不影響它的鍵。
 * - 其他沒有計時器的場地以 [absentVersion] 為版本。對局已不存在的場地移除計時器時，不留下自己的紀錄，改讓 [absentVersion]
 *   前進。
 * - 版本都來自同一個只增不減的序列，因此兩次都沒有計時器、而且鍵相同，代表期間這個場地沒有過計時器。
 *
 * @property clearGeneration 每次清除全部計時器時前進的世代。
 * @property venues 以場地索引、目前有計時器的場地的計時內容。
 * @property removedVersions 以場地索引、目前沒有計時器但仍有對局的場地最後一次移除計時器時分配的版本，與場地版本共用同一個序列。
 * @property absentVersion 不在 [venues] 也不在 [removedVersions] 的場地的版本；最後一次移除對局已不存在的場地的計時器時分配，
 *   還沒有過時為 0。
 */
data class DecisionTimerSamples(
    val clearGeneration: Long,
    val venues: Map<Uuid, VenueDecisionTimers>,
    val removedVersions: Map<Uuid, Long>,
    val absentVersion: Long,
) {
    /**
     * 場地在這份樣本中的比較鍵。
     *
     * @param venueId 場地。
     * @return 清除世代與場地版本。沒有計時器的場地版本見 [removedVersions] 與 [absentVersion]。
     */
    fun keyOf(venueId: Uuid): DecisionTimerKey = DecisionTimerKey(clearGeneration, venues[venueId]?.version ?: removedVersions[venueId] ?: absentVersion)

    /**
     * 場地目前的計時器。
     *
     * @param venueId 場地。
     * @return 以玩家索引的計時器。沒有時為空。
     */
    fun timersOf(venueId: Uuid): Map<Uuid, ActiveDecisionTimer> = venues[venueId]?.timers.orEmpty()
}
