package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionDto
import kotlin.uuid.Uuid

/**
 * 吃、碰、槓會用到自己手上的哪些牌。
 *
 * 動作只提供完成後的牌面，所以依牌面找出手牌，並排除別人打出的那一張。牌面相同的牌分不出差別，手上比需要的多時取前面的。
 *
 * @param action 可以選擇的動作。
 * @param hand 自己的手牌與牌面素材鍵。
 * @return 會用到的手牌。不是吃、碰、槓時為空集合。
 */
internal fun calledHandTiles(action: PlayerDecisionActionDto, hand: List<Pair<Uuid, String>>): Set<Uuid> {
    val shown = action.previewTileAssetKeys
    val claimed = when (action.actionId) {
        BuiltInGameActionIds.CHI -> action.claimedTileIndex
        // 別人打出的牌排在最後。
        BuiltInGameActionIds.PON, BuiltInGameActionIds.KAN_OPEN -> shown.lastIndex
        BuiltInGameActionIds.KAN_CLOSED, BuiltInGameActionIds.KAN_ADDED -> null
        else -> return emptySet()
    }
    val needed = shown.filterIndexed { index, _ -> index != claimed }.groupingBy { it }.eachCount()
    return needed.flatMapTo(mutableSetOf()) { (assetKey, count) -> hand.filter { it.second == assetKey }.take(count).map { it.first } }
}
