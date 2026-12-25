package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder

import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.PrivateHandLayout
import kotlin.uuid.Uuid

/**
 * 判斷本機排列的手牌何時交回共享呈現。倒牌與攤牌動畫由共享呈現播放。
 *
 * - 整副手牌已翻成正面時整副交回，見 [isReleased]。
 * - 即將攤開的手牌等共享呈現排序時逐張交回，見 [releaseOnMoveIds]。桌況比排序的動畫先抵達，提早交回會露出共享呈現與牌面無關的順序。
 */
object LocalHandRelease {
    /**
     * 整副手牌已翻成正面時，交回共享呈現。
     *
     * @param handIds 立牌與摸牌位的牌。
     * @param faceUpIds 已翻成正面的牌。
     * @return 需要交回共享呈現時為 true。
     */
    fun isReleased(
        handIds: Set<Uuid>,
        faceUpIds: Set<Uuid>,
    ): Boolean = handIds.isNotEmpty() && faceUpIds.containsAll(handIds)

    /**
     * 共享呈現一換位置就交回的牌，見 [PrivateHandLayout.update]：作為結算證據公開的牌，以及已完成的主人的整副手牌。
     *
     * @param ownerId 手牌的主人。
     * @param handIds 本機排列中的立牌與摸牌位的牌。
     * @param finishedPlayerIds 已完成的玩家。
     * @param publicEvidenceIds 作為結算證據公開的牌。
     * @return 等共享呈現換位置才交回的牌。
     */
    fun releaseOnMoveIds(
        ownerId: Uuid,
        handIds: Set<Uuid>,
        finishedPlayerIds: Set<Uuid>,
        publicEvidenceIds: Set<Uuid>,
    ): Set<Uuid> = if (ownerId in finishedPlayerIds) publicEvidenceIds + handIds else publicEvidenceIds
}
