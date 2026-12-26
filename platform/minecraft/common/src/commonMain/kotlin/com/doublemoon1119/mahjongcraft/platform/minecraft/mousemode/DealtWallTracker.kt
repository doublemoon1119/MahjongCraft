package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.uuid.Uuid

/**
 * 記住發完牌之後要藏起來的牌牆。
 *
 * - 砌牌牆與發牌期間照常顯示，每一家的手牌都立好之後才藏起整副牌牆，包含不會摸到的保留牌。
 * - 摸走的牌不再屬於牌牆，馬上看得到。
 * - 換到下一局時，上一局留在桌上、還沒清掉的牌牆繼續藏著，新的牌牆從砌牌牆開始顯示。
 */
class DealtWallTracker {
    /** 目前這一局還在牌牆中的牌。 */
    private var wall: Set<Uuid> = emptySet()

    /** 目前這一局是否已經發完牌。 */
    private var isDealt = false

    /** 要藏起來的牌。 */
    var hiddenIds: Set<Uuid> = emptySet()
        private set

    /**
     * 更新到目前的牌牆。
     *
     * @param wallIds 還在牌牆中的牌，包含保留牌。
     * @param handsDealt 每一家的手牌是否都已經立在桌上。
     */
    fun update(wallIds: Set<Uuid>, handsDealt: Boolean) {
        // 同一局的牌牆只會變少，出現新的牌就是換了一局。
        if (!wall.containsAll(wallIds)) isDealt = false
        wall = wallIds
        isDealt = isDealt || handsDealt
        hiddenIds = if (isDealt) wallIds else hiddenIds - wallIds
    }

    /** 忘記目前的牌牆，全部照常顯示。 */
    fun clear() {
        wall = emptySet()
        isDealt = false
        hiddenIds = emptySet()
    }
}
