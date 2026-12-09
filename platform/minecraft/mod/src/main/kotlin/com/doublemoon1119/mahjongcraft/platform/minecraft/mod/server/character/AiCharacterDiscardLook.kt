package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character

import net.minecraft.world.phys.Vec3
import kotlin.uuid.Uuid

/**
 * 一次已成立捨牌的公開注視目標，不保存手牌中的動畫起點。
 *
 * @property matchId 捨牌所屬的場次。
 * @property tileId 已打出的公開牌張 UUID。
 * @property position 牌河配置的公開位置。
 * @property expiresAt 停止短暫注視的主執行緒 tick。
 */
internal class AiCharacterDiscardLook(
    val matchId: Uuid,
    val tileId: Uuid,
    val position: Vec3,
    val expiresAt: Long,
) {
    /**
     * 檢查目標是否仍是這一場本局牌河中未被取走的牌。同一個種子的新場有相同的牌張 UUID，不沿用舊場的目標。
     *
     * @param tick 目前主執行緒 tick。
     * @param currentMatchId 場地目前的場次。
     * @param discardIds 目前公開牌河中仍存在的牌張 UUID。
     * @return 目標屬於目前的場次、仍存在且未逾期時為 true。
     */
    fun isCurrent(tick: Long, currentMatchId: Uuid, discardIds: Set<Uuid>): Boolean = tick <= expiresAt && matchId == currentMatchId && tileId in discardIds
}
